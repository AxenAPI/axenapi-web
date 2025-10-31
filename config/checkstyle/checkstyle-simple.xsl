<?xml version="1.0" encoding="UTF-8"?>
<xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform">
    <xsl:output method="html" indent="yes"/>
    <xsl:decimal-format decimal-separator="." grouping-separator=","/>

    <xsl:template match="checkstyle">
        <html>
            <head>
                <title>Checkstyle Report</title>
                <style type="text/css">
                    body {
                        font-family: Arial, sans-serif;
                        margin: 20px;
                        background-color: #f5f5f5;
                    }
                    h1 {
                        color: #333;
                        border-bottom: 2px solid #4CAF50;
                        padding-bottom: 10px;
                    }
                    h2 {
                        color: #555;
                        margin-top: 30px;
                    }
                    table {
                        width: 100%;
                        border-collapse: collapse;
                        background-color: white;
                        box-shadow: 0 2px 4px rgba(0,0,0,0.1);
                        margin-bottom: 20px;
                    }
                    th {
                        background-color: #4CAF50;
                        color: white;
                        padding: 12px;
                        text-align: left;
                        font-weight: bold;
                    }
                    td {
                        padding: 10px;
                        border-bottom: 1px solid #ddd;
                    }
                    tr:hover {
                        background-color: #f5f5f5;
                    }
                    .error {
                        color: #d32f2f;
                        font-weight: bold;
                    }
                    .warning {
                        color: #f57c00;
                        font-weight: bold;
                    }
                    .info {
                        color: #1976d2;
                    }
                    .summary {
                        background-color: white;
                        padding: 20px;
                        border-radius: 5px;
                        box-shadow: 0 2px 4px rgba(0,0,0,0.1);
                        margin-bottom: 30px;
                    }
                    .summary-item {
                        display: inline-block;
                        margin-right: 30px;
                        font-size: 18px;
                    }
                    .file-name {
                        font-weight: bold;
                        color: #333;
                    }
                </style>
            </head>
            <body>
                <h1>Checkstyle Report - Oracle Code Style</h1>
                
                <div class="summary">
                    <div class="summary-item">
                        <span>Total Files: </span>
                        <span><xsl:value-of select="count(file)"/></span>
                    </div>
                    <div class="summary-item">
                        <span class="error">Errors: </span>
                        <span><xsl:value-of select="count(file/error[@severity='error'])"/></span>
                    </div>
                    <div class="summary-item">
                        <span class="warning">Warnings: </span>
                        <span><xsl:value-of select="count(file/error[@severity='warning'])"/></span>
                    </div>
                    <div class="summary-item">
                        <span class="info">Info: </span>
                        <span><xsl:value-of select="count(file/error[@severity='info'])"/></span>
                    </div>
                </div>

                <xsl:apply-templates select="file[error]"/>
                
                <xsl:if test="not(file/error)">
                    <div class="summary">
                        <h2 style="color: #4CAF50;">✓ No violations found! Code quality is excellent.</h2>
                    </div>
                </xsl:if>
            </body>
        </html>
    </xsl:template>

    <xsl:template match="file">
        <h2>
            <span class="file-name">
                <xsl:value-of select="@name"/>
            </span>
        </h2>
        <table>
            <tr>
                <th>Line</th>
                <th>Column</th>
                <th>Severity</th>
                <th>Message</th>
                <th>Source</th>
            </tr>
            <xsl:apply-templates select="error"/>
        </table>
    </xsl:template>

    <xsl:template match="error">
        <tr>
            <td><xsl:value-of select="@line"/></td>
            <td><xsl:value-of select="@column"/></td>
            <td>
                <span>
                    <xsl:attribute name="class">
                        <xsl:value-of select="@severity"/>
                    </xsl:attribute>
                    <xsl:value-of select="@severity"/>
                </span>
            </td>
            <td><xsl:value-of select="@message"/></td>
            <td><xsl:value-of select="@source"/></td>
        </tr>
    </xsl:template>
</xsl:stylesheet>
